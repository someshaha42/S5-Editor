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

private val GraphBackdrop = Color(0xFF474C57)
private val GraphRailBg = Color(0xFF2B2F37)
private val GraphActiveTabBg = Color(0xFF191C22)
private val GraphAccentOrange = Color(0xFFEF6C44)
private val GraphHandleYellow = Color(0xFFF6C334)
private val GraphCurveHalo = Color(0x80FFFFFF)
private val GraphGridMinor = Color(0x22FFFFFF)
private val GraphGridMajor = Color(0x45FFFFFF)
private val GraphFrameStroke = Color(0x90FFFFFF)
private val GraphInactiveIcon = Color(0xFFDDE1E8)

/**
 * Embedded bottom Option Panel body for the 3-tab Keyframe Graph editor
 * matching the reference video:
 * - Left: clean interactive graph canvas (Bezier / Bounce / Step)
 * - Right: vertical 3-tab rail with live mini curve icons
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

    val palette = LocalS5Palette.current
    // 0 = none, 1 = primary/p1/yellow, 2 = secondary/p2/white
    var activeHandle by remember(state.activeTab) { mutableIntStateOf(0) }

    // Generous outer margins keep every handle far away from Android edge-swipe back & home gestures.
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgTop)
            .padding(start = 34.dp, end = 28.dp, top = 12.dp, bottom = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, palette.borderSubtle.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
                .background(GraphBackdrop)
        ) {
            // Left: Interactive Graph Canvas
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .systemGestureExclusion()
                    .pointerInput(state.activeTab) {
                        detectDragGestures(
                            onDragStart = { startOffset ->
                                val padX = 24.dp.toPx()
                                val padY = 22.dp.toPx()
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
                                    val yellowPos = Offset(padX + stepX * w, padY + h)
                                    val whiteXNorm = (stepX + safeStep.rampSmoothness * (1f - stepX)).coerceIn(0f, 1f)
                                    val whitePos = Offset(
                                        padX + whiteXNorm * w,
                                        padY + (1f - safeStep.strength.coerceIn(0.08f, 1f)) * h
                                    )
                                    val dYellow = hypot(startOffset.x - yellowPos.x, startOffset.y - yellowPos.y)
                                    val dWhite = hypot(startOffset.x - whitePos.x, startOffset.y - whitePos.y)
                                    activeHandle = if (dYellow <= dWhite) 1 else 2
                                }
                            }
                        },
                        onDragEnd = { activeHandle = 0 },
                        onDragCancel = { activeHandle = 0 }
                    ) { change, _ ->
                        change.consume()
                        val padX = 24.dp.toPx()
                        val padY = 22.dp.toPx()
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
                                    // Yellow handle: drag horizontally to control number of steps
                                    val safeX = nx.coerceIn(0.05f, 1f)
                                    val newCount = (1f / safeX)
                                        .roundToInt()
                                        .coerceIn(KeyframeGraphService.MIN_STEP_COUNT, KeyframeGraphService.MAX_STEP_COUNT)
                                    latestUpdateStep(currentStep.copy(stepCount = newCount))
                                } else if (activeHandle == 2) {
                                    // White handle: horizontal drag past yellow smooths risers; vertical drag blends strength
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
                val padX = 24.dp.toPx()
                val padY = 22.dp.toPx()
                val w = (size.width - padX * 2f).coerceAtLeast(1f)
                val h = (size.height - padY * 2f).coerceAtLeast(1f)
                val origin = Offset(padX, padY + h)
                val endPt = Offset(padX + w, padY)

                // Fine grid background (20 x 20 minor divisions, major every 5)
                val minorDiv = 20
                for (i in 0..minorDiv) {
                    val isMajor = i % 5 == 0
                    val x = padX + (w * i / minorDiv.toFloat())
                    val y = padY + (h * i / minorDiv.toFloat())
                    val color = if (isMajor) GraphGridMajor else GraphGridMinor
                    val strokeW = if (isMajor) 1.dp.toPx() else 0.7.dp.toPx()
                    drawLine(color, Offset(x, padY), Offset(x, padY + h), strokeW)
                    drawLine(color, Offset(padX, y), Offset(padX + w, y), strokeW)
                }

                // Dashed outer frame matching the reference video
                val frameDash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()), 0f)
                drawRect(
                    color = GraphFrameStroke,
                    topLeft = Offset(padX, padY),
                    size = Size(w, h),
                    style = Stroke(width = 1.dp.toPx(), pathEffect = frameDash)
                )

                // Vertical dashed playhead progress line within the keyframe segment
                val progressLineX = state.segmentProgress?.coerceIn(0f, 1f)
                if (progressLineX != null) {
                    val px = padX + progressLineX * w
                    drawLine(
                        color = Color.White.copy(alpha = 0.85f),
                        start = Offset(px, padY),
                        end = Offset(px, padY + h),
                        strokeWidth = 1.8.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx()), 0f)
                    )
                }

                // Build curve path for active tab
                val curvePath = Path()
                val haloPath = Path()
                when (state.activeTab) {
                    KeyframeGraphTab.BEZIER -> {
                        val valid = BezierCurveService.validateCurve(state.draftCurve)
                        val steps = 96
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val yVal = BezierCurveService.evaluate(t, valid).progress
                            val cx = padX + t * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) {
                                curvePath.moveTo(cx, cy)
                                haloPath.moveTo(cx, cy - 1.5.dp.toPx())
                            } else {
                                curvePath.lineTo(cx, cy)
                                haloPath.lineTo(cx, cy - 1.5.dp.toPx())
                            }
                        }

                        // Soft white underglow curve + crisp coral-orange main curve
                        drawPath(haloPath, color = GraphCurveHalo, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
                        drawPath(curvePath, color = GraphAccentOrange, style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                        // Solid white tangent arms + white circular handles
                        val p1 = Offset(padX + valid.controlPoint1.x * w, padY + (1f - valid.controlPoint1.y) * h)
                        val p2 = Offset(padX + valid.controlPoint2.x * w, padY + (1f - valid.controlPoint2.y) * h)
                        drawLine(Color.White, origin, p1, strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(Color.White, endPt, p2, strokeWidth = 2.6.dp.toPx(), cap = StrokeCap.Round)

                        // Small orange endpoint dots
                        drawCircle(GraphAccentOrange, radius = 4.dp.toPx(), center = origin)
                        drawCircle(GraphAccentOrange, radius = 4.dp.toPx(), center = endPt)

                        // White circular handles (slightly larger halo when actively dragged)
                        val r1 = if (activeHandle == 1) 11.5.dp.toPx() else 10.dp.toPx()
                        val r2 = if (activeHandle == 2) 11.5.dp.toPx() else 10.dp.toPx()
                        if (activeHandle == 1) drawCircle(Color.White.copy(alpha = 0.25f), radius = 19.dp.toPx(), center = p1)
                        if (activeHandle == 2) drawCircle(Color.White.copy(alpha = 0.25f), radius = 19.dp.toPx(), center = p2)
                        drawCircle(Color.White, radius = r1, center = p1)
                        drawCircle(Color.White, radius = r2, center = p2)
                    }

                    KeyframeGraphTab.BOUNCE -> {
                        val safeBounce = KeyframeGraphService.sanitizeBounce(state.draftBounce)
                        val steps = maxOf(180, ((1f / safeBounce.handleX) * 20f).toInt()).coerceAtMost(460)
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val yVal = KeyframeGraphService.evaluateBounce(t, safeBounce)
                            val cx = padX + t * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) {
                                curvePath.moveTo(cx, cy)
                                haloPath.moveTo(cx, cy - 1.2.dp.toPx())
                            } else {
                                curvePath.lineTo(cx, cy)
                                haloPath.lineTo(cx, cy - 1.2.dp.toPx())
                            }
                        }

                        drawPath(haloPath, color = GraphCurveHalo, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(curvePath, color = GraphAccentOrange, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                        // Small orange endpoint dots
                        drawCircle(GraphAccentOrange, radius = 4.dp.toPx(), center = origin)
                        drawCircle(GraphAccentOrange, radius = 4.dp.toPx(), center = endPt)

                        // Single yellow draggable valley handle
                        val handlePos = Offset(
                            padX + safeBounce.handleX * w,
                            padY + (1f - safeBounce.handleY) * h
                        )
                        val r = if (activeHandle == 1) 12.dp.toPx() else 10.5.dp.toPx()
                        if (activeHandle == 1) {
                            drawCircle(GraphHandleYellow.copy(alpha = 0.28f), radius = 20.dp.toPx(), center = handlePos)
                        }
                        drawCircle(GraphHandleYellow, radius = r, center = handlePos)
                    }

                    KeyframeGraphTab.STEP -> {
                        val safeStep = KeyframeGraphService.sanitizeStep(state.draftStep)
                        val steps = maxOf(180, safeStep.stepCount * 24).coerceAtMost(420)
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val yVal = KeyframeGraphService.evaluateStep(t, safeStep)
                            val cx = padX + t * w
                            val cy = padY + (1f - yVal) * h
                            if (i == 0) {
                                curvePath.moveTo(cx, cy)
                                haloPath.moveTo(cx, cy - 1.2.dp.toPx())
                            } else {
                                curvePath.lineTo(cx, cy)
                                haloPath.lineTo(cx, cy - 1.2.dp.toPx())
                            }
                        }

                        drawPath(haloPath, color = GraphCurveHalo, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawPath(curvePath, color = GraphAccentOrange, style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

                        // Small orange endpoint dots
                        drawCircle(GraphAccentOrange, radius = 4.dp.toPx(), center = origin)
                        drawCircle(GraphAccentOrange, radius = 4.dp.toPx(), center = endPt)

                        // Yellow bottom step-count handle + white ramp/strength handle connected by white line
                        val stepX = (1f / safeStep.stepCount.toFloat()).coerceIn(0.05f, 1f)
                        val yellowPos = Offset(padX + stepX * w, padY + h)
                        val whiteXNorm = (stepX + safeStep.rampSmoothness * (1f - stepX)).coerceIn(0f, 1f)
                        val whitePos = Offset(
                            padX + whiteXNorm * w,
                            padY + (1f - safeStep.strength.coerceIn(0.08f, 1f)) * h
                        )

                        drawLine(
                            color = Color.White,
                            start = yellowPos,
                            end = whitePos,
                            strokeWidth = 2.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )

                        val ry = if (activeHandle == 1) 12.dp.toPx() else 10.5.dp.toPx()
                        val rw = if (activeHandle == 2) 12.dp.toPx() else 10.5.dp.toPx()
                        if (activeHandle == 1) {
                            drawCircle(GraphHandleYellow.copy(alpha = 0.28f), radius = 20.dp.toPx(), center = yellowPos)
                        }
                        if (activeHandle == 2) {
                            drawCircle(Color.White.copy(alpha = 0.28f), radius = 20.dp.toPx(), center = whitePos)
                        }
                        drawCircle(GraphHandleYellow, radius = ry, center = yellowPos)
                        drawCircle(Color.White, radius = rw, center = whitePos)
                    }
                }
            }

            if (state.segment == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xAA191C22))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Add 2+ keyframes to animate",
                        color = Color(0xFFDDE1E8),
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // Right: Vertical 3-Tab Graph Style Rail matching the reference video
        Column(
            modifier = Modifier
                .width(62.dp)
                .fillMaxHeight()
                .background(GraphRailBg)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            KeyframeGraphTab.entries.forEach { tab ->
                val isSelected = state.activeTab == tab
                GraphStyleTabButton(
                    tab = tab,
                    isSelected = isSelected,
                    onClick = { onSelectTab(tab) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                )
            }
        }
    }
    }
}

@Composable
private fun GraphStyleTabButton(
    tab: KeyframeGraphTab,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isSelected) GraphActiveTabBg else Color.Transparent
    val borderMod = if (isSelected) {
        Modifier.border(1.dp, GraphAccentOrange.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .then(borderMod)
            .semantics {
                contentDescription = "${tab.label} graph style"
                selected = isSelected
            }
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag("keyframe_graph_tab_${tab.name.lowercase()}"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(38.dp)) {
            val w = size.width
            val h = size.height
            val pad = 4.dp.toPx()
            val gw = w - pad * 2f
            val gh = h - pad * 2f
            val strokeColor = if (isSelected) GraphAccentOrange else GraphInactiveIcon
            val detailColor = if (isSelected) Color.White else GraphInactiveIcon

            when (tab) {
                KeyframeGraphTab.BEZIER -> {
                    // Subtle S-curve with two tangent handle dots
                    val path = Path().apply {
                        moveTo(pad, pad + gh)
                        cubicTo(
                            pad + gw * 0.55f, pad + gh,
                            pad + gw * 0.45f, pad,
                            pad + gw, pad
                        )
                    }
                    drawLine(
                        color = detailColor.copy(alpha = if (isSelected) 0.9f else 0.7f),
                        start = Offset(pad, pad + gh),
                        end = Offset(pad + gw * 0.48f, pad + gh),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = detailColor.copy(alpha = if (isSelected) 0.9f else 0.7f),
                        start = Offset(pad + gw, pad),
                        end = Offset(pad + gw * 0.52f, pad),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawCircle(detailColor, radius = 2.5.dp.toPx(), center = Offset(pad + gw * 0.48f, pad + gh))
                    drawCircle(detailColor, radius = 2.5.dp.toPx(), center = Offset(pad + gw * 0.52f, pad))
                }

                KeyframeGraphTab.BOUNCE -> {
                    // Damped oscillating wave icon
                    val sampleBounce = BounceCurveData(handleX = 0.24f, handleY = 0.22f)
                    val path = Path()
                    val steps = 48
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps.toFloat()
                        val y = KeyframeGraphService.evaluateBounce(t, sampleBounce)
                        val px = pad + t * gw
                        val py = pad + (1f - y) * gh
                        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                    }
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }

                KeyframeGraphTab.STEP -> {
                    // Staircase icon with dot on the step riser
                    val stepPath = Path().apply {
                        moveTo(pad, pad + gh)
                        lineTo(pad + gw * 0.33f, pad + gh)
                        lineTo(pad + gw * 0.33f, pad + gh * 0.58f)
                        lineTo(pad + gw * 0.66f, pad + gh * 0.58f)
                        lineTo(pad + gw * 0.66f, pad + gh * 0.20f)
                        lineTo(pad + gw, pad + gh * 0.20f)
                    }
                    drawPath(
                        path = stepPath,
                        color = strokeColor,
                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawCircle(
                        color = detailColor,
                        radius = 2.4.dp.toPx(),
                        center = Offset(pad + gw * 0.33f, pad + gh)
                    )
                    drawCircle(
                        color = detailColor,
                        radius = 2.2.dp.toPx(),
                        center = Offset(pad + gw * 0.33f, pad + gh * 0.24f)
                    )
                }
            }
        }
    }
}
